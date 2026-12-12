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
package org.isoron.uhabits.sharing.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.AppCompatRadioButton
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.HabitColorScheme
import org.isoron.uhabits.utils.StyledResources
import kotlin.math.roundToInt

/** The kinds of buttons of docs/design/friends: one [PRIMARY] per screen. */
enum class ButtonKind { PRIMARY, SECONDARY, TEXT, DESTRUCTIVE }

/** Colors of chips and banners; they always carry words, color only supports them. */
enum class Tone { OK, WARN, AI, NEUTRAL, DANGER, INFO }

/**
 * The building blocks of the friends screens (docs/design/friends): flat
 * rounded cards, rows with a small label above the value, pill buttons. The
 * values come from the tokens of the design.
 */
class FriendsUi(val context: Context) {
    private val styled = StyledResources(context)

    /** Set on the screens of one habit: its color replaces the accent, as in the habit editor. */
    var habitColors: HabitColorScheme? = null

    fun color(attr: Int): Int = habitColors?.let {
        val color = when (attr) {
            R.attr.colorAccent -> it.main
            R.attr.onAccent -> it.onMain
            R.attr.accentSoft -> it.soft
            R.attr.accentSoftInk -> it.ink
            else -> return@let null
        }
        OPAQUE or color
    } ?: styled.getColor(attr)

    /** The accent as text on a card or the background, where the plain habit color may be too light. */
    private fun accentText(): Int = habitColors?.let { OPAQUE or it.ink } ?: color(R.attr.colorAccent)

    /** A switch in the colors of the screen, described by [description] for screen readers. */
    fun switch(checked: Boolean, description: CharSequence, onChange: (Boolean) -> Unit) = SwitchCompat(context).apply {
        isChecked = checked
        contentDescription = description
        val on = intArrayOf(android.R.attr.state_checked)
        val states = arrayOf(on, intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(color(R.attr.colorAccent), color(R.attr.editorMuted)))
        trackTintList = ColorStateList(states, intArrayOf(color(R.attr.accentSoft), color(R.attr.editorLine)))
        minimumHeight = dp(48)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        setOnCheckedChangeListener { _, value -> onChange(value) }
    }

    /** A card row with a radio button: one of several choices. */
    fun radioRow(title: CharSequence, note: CharSequence, checked: Boolean, onSelect: () -> Unit): View {
        val button = AppCompatRadioButton(context)
        button.isChecked = checked
        button.buttonTintList = ColorStateList.valueOf(color(R.attr.colorAccent))
        button.isClickable = false
        button.isFocusable = false
        button.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        button.layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        return row(title, lead = button, sublabel = note, onClick = onSelect).apply {
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = checked
                }
            }
        }
    }

    fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    private fun toneColors(tone: Tone): Pair<Int, Int> = when (tone) {
        Tone.OK -> color(R.attr.createBuildSoft) to color(R.attr.createBuildInk)
        Tone.WARN -> color(R.attr.warnSoft) to color(R.attr.warnInk)
        Tone.AI -> color(R.attr.createQuitSoft) to color(R.attr.createQuitInk)
        Tone.NEUTRAL -> color(R.attr.editorLine) to color(R.attr.contrast100)
        Tone.DANGER -> color(R.attr.dangerSoft) to color(R.attr.dangerInk)
        Tone.INFO -> color(R.attr.accentSoft) to color(R.attr.accentSoftInk)
    }

    fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun ripple(radius: Int) = RippleDrawable(
        ColorStateList.valueOf(color(R.attr.contrast20)),
        null,
        rounded(-1, radius)
    )

    fun column(vararg children: View) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        children.forEach { addView(it) }
    }

    // Text

    fun text(
        value: CharSequence,
        size: Float = 15f,
        colorAttr: Int = R.attr.contrast100,
        bold: Boolean = false,
        center: Boolean = false
    ) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color(colorAttr))
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (center) gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    fun heading(value: CharSequence, size: Float = 28f, center: Boolean = false) =
        text(value, size, bold = true, center = center).also { ViewCompat.setAccessibilityHeading(it, true) }

    /** A paragraph of body text with the gap below it. */
    fun paragraph(value: CharSequence, muted: Boolean = false, center: Boolean = false) =
        text(value, 15f, if (muted) R.attr.editorMuted else R.attr.contrast100, center = center)
            .also { it.margins(bottom = 12) }

    fun note(value: CharSequence, center: Boolean = false) =
        text(value, 13f, R.attr.editorMuted, center = center).also { it.margins(left = 4, right = 4, bottom = 12) }

    /** The heading of a section, above its cards. */
    fun section(value: CharSequence) = heading(value, 12f).apply {
        setTextColor(color(R.attr.editorMuted))
        margins(left = 4, top = 4, right = 4, bottom = 8)
    }

    // Cards and rows

    fun card(vararg children: View) = column(*children).apply {
        background = rounded(color(R.attr.editorCard), 20)
        clipToOutline = true
        dividerDrawable = GradientDrawable().apply {
            setColor(color(R.attr.editorLine))
            setSize(0, dp(1))
        }
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        margins(bottom = 12)
    }

    /**
     * A row of a card: [lead] (an avatar or icon), an optional small [label]
     * above the [value], and [tail] (a chip or a button) at the end.
     */
    fun row(
        value: CharSequence,
        label: CharSequence? = null,
        lead: View? = null,
        tail: View? = null,
        sublabel: CharSequence? = null,
        bold: Boolean = false,
        onClick: (() -> Unit)? = null
    ) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPadding(dp(18), dp(8), dp(18), dp(8))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        lead?.let {
            addView(it)
            it.margins(right = 12)
        }
        val texts = column()
        texts.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        label?.let { texts.addView(text(it, 12f, R.attr.editorMuted, bold = true)) }
        texts.addView(text(value, 17f, bold = bold))
        sublabel?.let { texts.addView(text(it, 12f, R.attr.editorMuted, bold = true)) }
        addView(texts)
        tail?.let {
            addView(it)
            it.margins(left = 8)
        }
        if (onClick != null) {
            foreground = ripple(0)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    /** A card with only text in it. */
    fun textCard(value: CharSequence) = card(
        text(value, 15f, R.attr.editorMuted).apply { setPadding(dp(18), dp(16), dp(18), dp(16)) }
    )

    /** The "›" at the end of a row that opens something. */
    fun chevron() = text("›", 17f, R.attr.editorMuted).apply {
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** A card row that is an input field, with its label above. */
    fun inputRow(label: CharSequence, value: String, hint: String, maxLength: Int? = null): Pair<View, EditText> {
        val input = EditText(context).apply {
            id = View.generateViewId()
            setText(value)
            this.hint = hint
            setSingleLine()
            background = null
            setPadding(0, dp(2), 0, dp(2))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(color(R.attr.contrast100))
            setHintTextColor(color(R.attr.editorMuted))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            maxLength?.let { filters = arrayOf(android.text.InputFilter.LengthFilter(it)) }
            minimumHeight = dp(48)
        }
        val title = text(label, 12f, R.attr.editorMuted, bold = true)
        title.labelFor = input.id
        val view = column(title, input)
        view.setPadding(dp(18), dp(8), dp(18), dp(8))
        return view to input
    }

    // Avatars and chips

    /**
     * A circle with the first letter, blue or teal by [id] so that it stays the
     * same; an AI assistant has a rounded square with a spark instead, so it is
     * never mistaken for a person.
     */
    fun avatar(name: String, id: String, ai: Boolean = false): View {
        val size = dp(40)
        val view: View = if (ai) {
            ImageView(context).apply {
                setImageResource(R.drawable.ic_ai_spark)
                imageTintList = ColorStateList.valueOf(color(R.attr.createQuitInk))
                scaleType = ImageView.ScaleType.CENTER
                background = rounded(color(R.attr.createQuitSoft), 14)
            }
        } else {
            val teal = id.sumOf { it.code } % 2 == 1
            val (fill, ink) = if (teal) toneColors(Tone.OK) else toneColors(Tone.INFO)
            val letter = name.trim().takeIf { it.isNotEmpty() }
                ?.let { String(Character.toChars(it.codePointAt(0))).uppercase() } ?: "?"
            text(letter, 17f, bold = true).apply {
                setTextColor(ink)
                gravity = Gravity.CENTER
                background = rounded(fill, 20)
            }
        }
        view.layoutParams = LinearLayout.LayoutParams(size, size)
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return view
    }

    fun chip(value: CharSequence, tone: Tone) = text(value, 12f, bold = true).apply {
        val (fill, ink) = toneColors(tone)
        setTextColor(ink)
        background = rounded(fill, 50)
        setPadding(dp(10), dp(2), dp(10), dp(2))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
    }

    /** The pill below a title, e.g. "From Anna · read only". */
    fun pill(value: CharSequence) = text(value, 13f, bold = true).apply {
        background = rounded(color(R.attr.editorCard), 50)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
    }

    // Buttons

    fun button(label: CharSequence, kind: ButtonKind = ButtonKind.PRIMARY, onClick: () -> Unit) =
        MaterialButton(context).apply {
            text = label
            isAllCaps = false
            letterSpacing = 0f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            val height = if (kind == ButtonKind.PRIMARY) 54 else 48
            insetTop = 0
            insetBottom = 0
            minHeight = dp(height)
            minimumHeight = dp(height)
            cornerRadius = dp(height / 2)
            stateListAnimator = null
            val fill = when (kind) {
                ButtonKind.PRIMARY -> color(R.attr.colorAccent)
                ButtonKind.SECONDARY -> color(R.attr.accentSoft)
                ButtonKind.TEXT -> 0
                ButtonKind.DESTRUCTIVE -> color(R.attr.dangerSoft)
            }
            val ink = when (kind) {
                ButtonKind.PRIMARY -> color(R.attr.onAccent)
                ButtonKind.SECONDARY -> color(R.attr.accentSoftInk)
                ButtonKind.TEXT -> accentText()
                ButtonKind.DESTRUCTIVE -> color(R.attr.dangerInk)
            }
            val disabled = intArrayOf(-android.R.attr.state_enabled)
            val disabledFill = if (kind == ButtonKind.TEXT) 0 else color(R.attr.editorLine)
            backgroundTintList = ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(disabledFill, fill))
            setTextColor(
                ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(color(R.attr.editorMuted), ink))
            )
            rippleColor = ColorStateList.valueOf(ink).withAlpha(RIPPLE_ALPHA)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            setOnClickListener { onClick() }
        }

    /** A small button at the end of a row. */
    fun rowButton(label: CharSequence, kind: ButtonKind = ButtonKind.PRIMARY, onClick: () -> Unit) =
        button(label, kind, onClick).apply {
            minWidth = dp(48)
            minimumWidth = dp(48)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minHeight = dp(48)
            minimumHeight = dp(48)
            cornerRadius = dp(24)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        }

    // Messages

    /** An amber or red box for "no connection" and errors. */
    fun banner(
        tone: Tone,
        title: CharSequence?,
        message: CharSequence,
        action: CharSequence? = null,
        onAction: () -> Unit = {}
    ): LinearLayout {
        val (fill, ink) = toneColors(tone)
        val view = column()
        view.background = rounded(fill, 16)
        view.setPadding(dp(16), dp(12), dp(16), dp(12))
        title?.let { view.addView(text(it, bold = true).apply { setTextColor(ink) }) }
        view.addView(text(message).apply { setTextColor(ink) })
        action?.let {
            val button = rowButton(it, ButtonKind.SECONDARY, onAction)
            view.addView(button)
            button.margins(top = 8)
        }
        view.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        view.margins(bottom = 12)
        return view
    }

    /** Technical information, closed until tapped. */
    fun details(summary: CharSequence, vararg children: View): LinearLayout {
        val body = column(*children)
        body.visibility = View.GONE
        val header = text("▸ $summary", 13f, R.attr.editorMuted, bold = true)
        header.minHeight = dp(48)
        header.gravity = Gravity.CENTER_VERTICAL
        header.isFocusable = true
        header.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
                info.addAction(
                    if (body.visibility == View.VISIBLE) {
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE
                    } else {
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND
                    }
                )
            }
        }
        header.setOnClickListener {
            val open = body.visibility != View.VISIBLE
            body.visibility = if (open) View.VISIBLE else View.GONE
            header.text = (if (open) "▾ " else "▸ ") + summary
        }
        return column(header, body).apply { margins(left = 4, right = 4, bottom = 12) }
    }

    /** One picture, one title, one or two sentences: empty states and results. */
    fun hero(emoji: String, title: CharSequence, message: CharSequence): LinearLayout {
        val picture = text(emoji, 56f, center = true)
        picture.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val view = column(
            picture,
            heading(title, 22f, center = true).apply { margins(top = 12, bottom = 8) },
            paragraph(message, muted = true, center = true)
        )
        view.setPadding(dp(12), dp(40), dp(12), dp(16))
        return view
    }

    /** A spinner with what is happening. */
    fun waiting(title: CharSequence, message: CharSequence? = null): LinearLayout {
        val spinner = ProgressBar(context)
        spinner.indeterminateTintList = ColorStateList.valueOf(color(R.attr.colorAccent))
        spinner.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val view = column(spinner, text(title, 15f, bold = true, center = true).apply { margins(top = 16) })
        message?.let { view.addView(paragraph(it, muted = true, center = true).apply { margins(top = 4) }) }
        view.setPadding(dp(12), dp(40), dp(12), dp(16))
        view.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        return view
    }

    /** Placeholder cards of the size of the friend cards, so that nothing jumps. */
    fun skeleton(count: Int): LinearLayout {
        val view = column()
        view.contentDescription = context.getString(R.string.friends_loading_list)
        repeat(count) {
            val circle = View(context)
            circle.background = rounded(color(R.attr.editorLine), 20)
            circle.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            val lines = column(bar(120), bar(200))
            lines.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            val row = LinearLayout(context)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(18), dp(12), dp(18), dp(12))
            row.addView(circle)
            circle.margins(right = 12)
            row.addView(lines)
            view.addView(card(row))
        }
        return view
    }

    private fun bar(width: Int) = View(context).apply {
        background = rounded(color(R.attr.editorLine), 7)
        layoutParams = LinearLayout.LayoutParams(dp(width), dp(14)).apply { setMargins(0, dp(4), 0, dp(4)) }
    }

    /** [content] with a transparent layer on top that takes every tap, e.g. a read-only habit row. */
    fun tappable(content: View, description: CharSequence, onClick: () -> Unit): FrameLayout {
        val frame = FrameLayout(context)
        frame.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        frame.addView(content)
        val layer = View(context)
        layer.foreground = ripple(0)
        layer.contentDescription = description
        layer.isFocusable = true
        layer.setOnClickListener { onClick() }
        frame.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        return frame
    }

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
        const val RIPPLE_ALPHA = 40
    }
}

/** Sets the margins (in dp) of a child of a [LinearLayout]; sides not given stay. */
fun View.margins(left: Int? = null, top: Int? = null, right: Int? = null, bottom: Int? = null) {
    val density = context.resources.displayMetrics.density
    fun px(value: Int?, old: Int) = value?.let { (it * density).roundToInt() } ?: old
    val params = (layoutParams as? LinearLayout.LayoutParams)
        ?: LinearLayout.LayoutParams(layoutParams?.width ?: WRAP_CONTENT, layoutParams?.height ?: WRAP_CONTENT)
    params.setMargins(
        px(left, params.leftMargin),
        px(top, params.topMargin),
        px(right, params.rightMargin),
        px(bottom, params.bottomMargin)
    )
    layoutParams = params
}
