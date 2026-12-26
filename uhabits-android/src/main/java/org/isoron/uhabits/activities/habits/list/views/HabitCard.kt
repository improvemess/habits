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

package org.isoron.uhabits.activities.habits.list.views

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PointF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import me.tatarka.inject.annotations.Inject
import org.isoron.platform.gui.FontAwesome
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.RingView
import org.isoron.uhabits.activities.common.views.StreakFlameView
import org.isoron.uhabits.activities.common.views.shortRes
import org.isoron.uhabits.core.models.PRIVATE_HABIT_NAME
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.ui.screens.habits.list.HabitCardState
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.sres

/**
 * A category is one rounded card: its header on top, the habits below, separated by thin lines (see #280).
 * [SINGLE] is a card of its own: a habit without category, or a collapsed header.
 */
enum class RowShape { SINGLE, TOP, MIDDLE, BOTTOM }

data class HabitCardViewState(
    val record: HabitCardState,
    val selected: Boolean,
    val buttonCount: Int,
    val showStreak: Boolean = false,
    /** The row only shows derived days (the history row of a category, see #199): nothing can be toggled. */
    val readOnly: Boolean = false,
    /** Set for the row of a category (see #261): arrow, streak, name and "+" are shown; the days are the derived history. */
    val category: CategoryRowState? = null,
    /** Where the row sits in its category card (see #280). */
    val shape: RowShape = RowShape.SINGLE
)

/**
 * [collapsed]: the habits of the category are hidden; the arrow in front of the name points right (see #198).
 * [streak]: the category streak in days, shown like the streak of a habit; [streakDone]: today is done.
 */
data class CategoryRowState(
    val collapsed: Boolean,
    val streak: Int,
    val streakDone: Boolean,
    /** What the header shows (see #414): the streak flame, the score ring or nothing; [score] is 0 to 1. */
    val display: StreakDisplay = StreakDisplay.STREAK,
    val score: Double = 0.0
)

class HabitCardView(
    @ActivityContext context: Context,
    checkmarkPanelFactory: CheckmarkPanelViewFactory,
    numberPanelFactory: NumberPanelViewFactory,
    private val controller: HabitCardListView.Controller
) : FrameLayout(context) {

    var checkmarkPanel: CheckmarkPanelView
    private var numberPanel: NumberPanelView
    private var innerFrame: LinearLayout
    private var label: TextView
    private var sharedIcon: TextView
    private var scoreRing: RingView
    private var streakFlame: StreakFlameView
    private var together: TextView
    private var nameColumn: LinearLayout
    private var columnsDivider: View
    private lateinit var arrow: ImageView
    private lateinit var addButton: ImageButton

    /** Called when the "+" of a category row is tapped. It is a separate tap target, so it never reaches the row itself. */
    var onAddClick: () -> Unit = {}

    private var dataOffset = 0
    private var state: HabitCardViewState? = null

    private var currentToggleTaskId = 0

    /**
     * The habit whose blurred name is shown for a moment (see #475). It only changes this card,
     * nothing is stored; a tap on the eye icon reveals (and a tap on the crossed-out eye hides again), so tap and long press of the row keep their meaning.
     */
    private var revealedId: Long? = null
    private val hideRevealRunnable = Runnable { hideReveal() }
    private lateinit var revealButton: ImageButton

    private fun hideReveal() {
        removeCallbacks(hideRevealRunnable)
        if (revealedId == null) return
        revealedId = null
        state?.let { setState(it) }
    }

    private fun reveal() {
        revealedId = state?.record?.id ?: return
        removeCallbacks(hideRevealRunnable)
        postDelayed(hideRevealRunnable, REVEAL_MILLIS)
        state?.let { setState(it) }
    }

    override fun onDetachedFromWindow() {
        hideReveal()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE) hideReveal()
    }

    fun setState(newState: HabitCardViewState) {
        state = newState
        val r = newState.record
        val c = getActiveColor(r)
        label.apply {
            // Private mode (see #241): a real blur from Android 12, masked dots before
            val blurred = r.blurred && revealedId != r.id
            text = if (blurred && SDK_INT < Build.VERSION_CODES.S) PRIVATE_HABIT_NAME else r.name
            setTextColor(c)
            typeface = Typeface.DEFAULT
            if (SDK_INT >= Build.VERSION_CODES.S) {
                setRenderEffect(
                    if (blurred) {
                        val radius = dp(6f)
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    } else {
                        null
                    }
                )
            }
        }
        // A card that is bound to another habit starts blurred again
        if (revealedId != null && revealedId != r.id) {
            removeCallbacks(hideRevealRunnable)
            revealedId = null
        }
        val revealed = revealedId != null
        revealButton.visibility = if (r.blurred) View.VISIBLE else View.GONE
        revealButton.setImageResource(if (revealed) R.drawable.ic_hide_name else R.drawable.ic_reveal_name)
        revealButton.contentDescription = context.getString(if (revealed) R.string.hide_name else R.string.reveal_name)
        sharedIcon.apply {
            setTextColor(c)
            visibility = if (r.isShared) View.VISIBLE else View.GONE
        }
        scoreRing.apply {
            setPercentage(r.score.toFloat())
            setPrecision(1.0f / 16)
            setColor(c)
            visibility = when {
                !r.streakDisplay.showsRing(newState.showStreak) -> View.GONE
                !r.hasTarget -> View.INVISIBLE
                else -> View.VISIBLE
            }
        }
        streakFlame.apply {
            color = c
            isArchived = r.archived
            streak = r.streak
            unitLabel = context.getString(r.streakUnit.shortRes)
            isActive = r.streakDoneToday
            visibility = when {
                !r.streakDisplay.showsFlame(newState.showStreak) -> View.GONE
                // The slot stays reserved, so that the names stay aligned (see #232)
                !r.hasStreak -> View.INVISIBLE
                else -> View.VISIBLE
            }
        }
        together.apply {
            // Joint habit: done by the user, others are missing (see #444)
            val state = r.together
            visibility = if (state == null) View.GONE else View.VISIBLE
            if (state != null) {
                val names = state.missing.joinToString(", ")
                text = context.getString(R.string.joint_counter, state.done, state.total, names)
                contentDescription = context.getString(R.string.joint_counter_description, state.done, state.total, names)
                setTextColor(c)
            }
        }
        checkmarkPanel.visibility = when (r.isNumerical) {
            true -> View.GONE
            false -> View.VISIBLE
        }
        numberPanel.visibility = when (r.isNumerical) {
            true -> View.VISIBLE
            false -> View.GONE
        }
        checkmarkPanel.setState(CheckmarkPanelState(r.checkmarks, c, r.notes, newState.buttonCount, r.isNegative, r.zz, r.beforeCreation, r.bridged))
        numberPanel.setState(
            NumberPanelState(
                r.checkmarks.map { it / 1000.0 },
                r.completed,
                c,
                r.unit,
                r.notes,
                newState.buttonCount,
                r.isNegative,
                r.zz,
                !r.hasTarget,
                r.isDuration,
                r.bridged,
                r.isTimeOfDay,
                r.proposal
            )
        )
        checkmarkPanel.readOnly = newState.readOnly
        numberPanel.readOnly = newState.readOnly
        applyCategory(newState.category, r)
        applyNameColumn(newState.category != null)
        applyShape(newState.shape)
        setSelected(newState.selected)
    }

    /**
     * The name on top, the streak as a second line below it (see #280). The slot of the streak stays
     * reserved while there is none, so the name never moves; without a streak display (the score ring
     * or score ring) the name may use two lines. The score ring takes the place of the streak.
     */
    private fun applyNameColumn(isCategory: Boolean) {
        val secondLine = streakFlame.visibility != View.GONE || scoreRing.visibility != View.GONE
        label.maxLines = if (secondLine || together.visibility == View.VISIBLE) 1 else 2
        // The arrow of a category brings its own space; otherwise the name needs some of its own
        val start = if (isCategory) dp(4f) else dp(14f)
        (nameColumn.layoutParams as LinearLayout.LayoutParams).marginStart = start.toInt()
        nameColumn.requestLayout()
    }

    /** Spacing and indentation of the row within its category card (see #280). */
    private fun applyShape(shape: RowShape) {
        val side = dim(R.dimen.listSideMargin).toInt()
        val gap = dp(3f).toInt()
        // Rows of one category are separated by a thin line (the page shows through), cards by a gap
        val bottom = if (shape == RowShape.TOP || shape == RowShape.MIDDLE) dp(1f).toInt() else gap
        setPadding(side, 0, side, bottom)
        val indent = if (shape == RowShape.MIDDLE || shape == RowShape.BOTTOM) dp(4f).toInt() else 0
        innerFrame.setPaddingRelative(indent, 0, 0, 0)
        innerFrame.elevation = if (shape == RowShape.SINGLE) dp(1f) else 0f
    }

    /** The row of a category (see #261): same line as a habit, with the arrow in front and the "+" behind the name. */
    private fun applyCategory(category: CategoryRowState?, r: HabitCardState) {
        arrow.visibility = if (category != null) View.VISIBLE else View.GONE
        addButton.visibility = if (category != null) View.VISIBLE else View.GONE
        if (category == null) return
        arrow.rotation = if (category.collapsed) -90f else 0f
        // The header reads as a title of the card, not as one more habit (see #280)
        label.setTextColor(sres.getColor(R.attr.contrast100))
        label.typeface = Typeface.DEFAULT_BOLD
        // Streak, score ring or nothing, as chosen for the category (see #414); DEFAULT counts as the streak
        val showScore = category.display == StreakDisplay.SCORE
        val showFlame = category.display != StreakDisplay.SCORE && category.display != StreakDisplay.NONE
        scoreRing.apply {
            setPercentage(category.score.toFloat())
            setPrecision(1.0f / 16)
            setColor(sres.getColor(R.attr.contrast60))
            contentDescription = context.getString(R.string.category_score, (category.score * 100).toInt())
            visibility = if (showScore) View.VISIBLE else View.GONE
        }
        streakFlame.apply {
            color = sres.getColor(R.attr.contrast60)
            isArchived = false
            streak = category.streak
            unitLabel = context.getString(R.string.streak_unit_days_short)
            isActive = category.streakDone
            contentDescription = context.getString(R.string.category_streak, category.streak)
            // The slot stays reserved, so the name does not move when the streak is 0 (see #280)
            visibility = when {
                !showFlame -> View.GONE
                category.streak > 0 -> View.VISIBLE
                else -> View.INVISIBLE
            }
        }
        // The days of a category are derived, so there is never an amount to enter
        checkmarkPanel.visibility = View.VISIBLE
        numberPanel.visibility = View.GONE
    }

    fun setDataOffset(offset: Int) {
        dataOffset = offset
        checkmarkPanel.setDataOffset(offset)
        numberPanel.setDataOffset(offset)
    }

    fun setScrollFraction(fraction: Float) {
        checkmarkPanel.setScrollFraction(fraction)
        numberPanel.setScrollFraction(fraction)
    }

    private fun getActiveColor(record: HabitCardState): Int {
        return when (record.archived) {
            true -> sres.getColor(R.attr.contrast60)
            false -> currentTheme().color(record.color).toInt()
        }
    }

    init {
        scoreRing = RingView(context).apply {
            val thickness = dp(3f)
            val ringSize = dp(13f).toInt()
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply {
                setMargins(0, dp(1f).toInt(), 0, dp(1f).toInt())
                gravity = Gravity.START
            }
            setThickness(thickness)
        }

        // Second line under the name, for habits and categories (see #280)
        streakFlame = StreakFlameView(context).apply {
            compact = true
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            visibility = GONE
        }

        together = TextView(context).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            textSize = 11f
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }

        label = TextView(context).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            if (SDK_INT >= Build.VERSION_CODES.Q) {
                breakStrategy = BREAK_STRATEGY_BALANCED
            }
        }

        nameColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            addView(label)
            addView(scoreRing)
            addView(streakFlame)
            addView(together)
        }

        arrow = ImageView(context).apply {
            setImageResource(R.drawable.ic_category_expanded)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(dp(24f).toInt(), dp(24f).toInt()).apply {
                leftMargin = dp(4f).toInt()
                gravity = Gravity.CENTER
            }
        }

        addButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_category_add)
            setBackgroundResource(R.drawable.category_add_bg)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = context.getString(R.string.add_habit_to_category)
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(dp(40f).toInt(), dp(44f).toInt()).apply {
                gravity = Gravity.CENTER
            }
            setOnClickListener { onAddClick() }
        }

        revealButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_reveal_name)
            setBackgroundResource(R.drawable.category_add_bg)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = context.getString(R.string.reveal_name)
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(dp(40f).toInt(), dp(44f).toInt()).apply {
                gravity = Gravity.CENTER
            }
            setOnClickListener { if (revealedId == null) reveal() else hideReveal() }
        }

        sharedIcon = TextView(context).apply {
            text = FontAwesome.SHARE
            typeface = InterfaceUtils.getFontAwesome(context)
            textSize = 12f
            contentDescription = resources.getString(R.string.shared_icon)
            val margin = dp(6f).toInt()
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                // Room to the line of the day columns
                setMargins(0, dp(1f).toInt(), margin, dp(1f).toInt())
                gravity = Gravity.CENTER
            }
            visibility = GONE
        }

        checkmarkPanel = checkmarkPanelFactory.create().apply {
            onToggle = { date, value, notes ->
                triggerRipple(date)
                val location = getAbsoluteButtonLocation(date)
                editableState()?.record?.id?.let { habitId ->
                    controller.onToggle(
                        habitId,
                        date,
                        value,
                        notes,
                        location.x,
                        location.y
                    )
                }
            }
            onEdit = { date ->
                triggerRipple(date)
                val location = getAbsoluteButtonLocation(date)
                editableState()?.record?.id?.let { habitId ->
                    controller.onEdit(habitId, date, location.x, location.y)
                }
            }
        }

        numberPanel = numberPanelFactory.create().apply {
            visibility = GONE
            onIncrement = { date ->
                triggerRipple(date)
                val location = getAbsoluteButtonLocation(date)
                editableState()?.record?.id?.let { habitId ->
                    controller.onIncrement(habitId, date, location.x, location.y)
                }
            }
            onEdit = { date ->
                triggerRipple(date)
                val location = getAbsoluteButtonLocation(date)
                editableState()?.record?.id?.let { habitId ->
                    controller.onEdit(habitId, date, location.x, location.y)
                }
            }
        }

        // Clear edge between the name and the day columns (the header draws the same line).
        columnsDivider = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(2f).toInt(), MATCH_PARENT)
            setBackgroundColor(sres.getColor(R.attr.contrast40))
        }

        innerFrame = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            elevation = dp(1f)

            addView(arrow)
            addView(nameColumn)
            addView(addButton)
            addView(revealButton)
            addView(sharedIcon)
            addView(columnsDivider)
            addView(checkmarkPanel)
            addView(numberPanel)

            setOnTouchListener { v, event ->
                v.background.setHotspot(event.x, event.y)
                false
            }
        }

        clipToPadding = false
        layoutParams = LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        val margin = dim(R.dimen.listSideMargin).toInt()
        setPadding(margin, 0, margin, dp(3f).toInt())
        addView(innerFrame)
    }

    override fun setSelected(isSelected: Boolean) {
        super.setSelected(isSelected)
        updateBackground(isSelected)
    }

    private fun editableState(): HabitCardViewState? = state?.takeIf { !it.readOnly }

    fun triggerRipple(date: LocalDate) {
        if (state?.readOnly == true) return
        val location = getRelativeButtonLocation(date)
        triggerRipple(location.x, location.y)
    }

    private fun getRelativeButtonLocation(date: LocalDate): PointF {
        val today = getToday()
        val offset = date.daysUntil(today) - dataOffset
        val panel = when (state?.record?.isNumerical == true) {
            true -> numberPanel
            false -> checkmarkPanel
        }
        val button = panel.buttons[offset]
        val y = button.height / 2.0f
        val x = panel.x + button.x + (button.width / 2).toFloat()
        return PointF(x, y)
    }

    private fun getAbsoluteButtonLocation(date: LocalDate): PointF {
        val containerLocation = IntArray(2)
        this.getLocationInWindow(containerLocation)
        val relButtonLocation = getRelativeButtonLocation(date)
        val windowInsets = rootWindowInsets
        val xInset = windowInsets?.displayCutout?.safeInsetLeft ?: 0
        val yInset = if (SDK_INT <= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            windowInsets?.systemWindowInsetTop ?: 0
        } else {
            0
        }
        return PointF(
            containerLocation[0].toFloat() + relButtonLocation.x - xInset,
            containerLocation[1].toFloat() + relButtonLocation.y - yInset
        )
    }

    private fun triggerRipple(x: Float, y: Float) {
        val background = innerFrame.background
        background.setHotspot(x, y)
        background.state = intArrayOf(
            android.R.attr.state_pressed,
            android.R.attr.state_enabled
        )
        Handler().postDelayed({ background.state = intArrayOf() }, 25)
    }

    /**
     * Rounded card in the colors of the habit editor (see #280): the corners follow the [RowShape],
     * the header of a category is tinted like the dividers of the editor.
     */
    private fun updateBackground(isSelected: Boolean) {
        val shape = state?.shape ?: RowShape.SINGLE
        val radius = dim(R.dimen.listRowRadius)
        val top = if (shape == RowShape.SINGLE || shape == RowShape.TOP) radius else 0f
        val bottom = if (shape == RowShape.SINGLE || shape == RowShape.BOTTOM) radius else 0f
        val corners = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        val fillColor = when {
            isSelected -> sres.getColor(R.attr.highlightedBackgroundColor)
            state?.category != null -> sres.getColor(R.attr.editorLine)
            else -> sres.getColor(R.attr.editorCard)
        }
        val fill = GradientDrawable().apply {
            cornerRadii = corners
            setColor(fillColor)
            if (isSelected) setStroke(dp(2f).toInt(), sres.getColor(R.attr.contrast60))
        }
        val mask = GradientDrawable().apply {
            cornerRadii = corners
            setColor(0xFFFFFFFF.toInt())
        }
        innerFrame.background = RippleDrawable(ColorStateList.valueOf(sres.getColor(R.attr.contrast20)), fill, mask)
    }

    companion object {
        /** How long a revealed name stays readable (see #475). */
        const val REVEAL_MILLIS = 10_000L

        fun (() -> Unit).delay(delayInMillis: Long) {
            Handler(Looper.getMainLooper()).postDelayed(this, delayInMillis)
        }
    }
}

class HabitCardViewHolder(itemView: HabitCardView) : RecyclerView.ViewHolder(itemView)

@Inject
class HabitCardViewFactory(
    @ActivityContext val context: Context,
    private val checkmarkPanelFactory: CheckmarkPanelViewFactory,
    private val numberPanelFactory: NumberPanelViewFactory,
    private val controller: Lazy<HabitCardListController>
) {
    fun create() = HabitCardView(context, checkmarkPanelFactory, numberPanelFactory, controller.value)
}
