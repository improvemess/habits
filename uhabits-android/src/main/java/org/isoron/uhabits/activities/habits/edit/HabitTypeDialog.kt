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

package org.isoron.uhabits.activities.habits.edit

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.AttrRes
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.databinding.SelectHabitTypeBinding
import org.isoron.uhabits.intents.IntentFactory

/**
 * The two steps in front of the editor (see #169): build or break (or only record values), then
 * the kind of the habit. Shown as a page in the card design of the editor.
 */
class HabitTypeDialog : AppCompatDialogFragment() {
    // The dialog stays open behind the edit screen, so that "back" there
    // returns to the type step. It closes once the habit has been saved.
    private val editLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // The result arrives before the list activity is started again, i.e.
        // after its state was saved; a plain dismiss() would throw there.
        if (result.resultCode == Activity.RESULT_OK) dismissAllowingStateLoss()
    }

    /** Category preselected in the editor, from the "+" of a list header (see #197); empty otherwise. */
    private val category: String get() = arguments?.getString("category") ?: ""

    override fun getTheme() = R.style.CreateHabitDialog

    /** Soft background and readable text color of a direction, from the current theme. */
    private class Tone(val soft: Int, val ink: Int)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val binding = SelectHabitTypeBinding.inflate(inflater, container, false)
        val context = binding.root.context

        fun color(@AttrRes attr: Int): Int {
            val value = TypedValue()
            context.theme.resolveAttribute(attr, value, true)
            return value.data
        }

        val build = Tone(color(R.attr.createBuildSoft), color(R.attr.createBuildInk))
        val quit = Tone(color(R.attr.createQuitSoft), color(R.attr.createQuitInk))
        val neutral = Tone(color(R.attr.editorLine), color(R.attr.editorMuted))

        fun tone(icon: View, example: TextView, tone: Tone) {
            icon.backgroundTintList = ColorStateList.valueOf(tone.soft)
            ((icon as ViewGroup).getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(tone.ink)
            example.setTextColor(tone.ink)
        }

        tone(binding.buildIcon, binding.buildExample, build)
        tone(binding.quitIcon, binding.quitExample, quit)
        tone(binding.recordIcon, binding.recordExample, neutral)

        // The page fills the screen: keep the content out of the system bars
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        var negative = false
        var inTypeStep = false

        fun showTypeStep(isNegative: Boolean) {
            negative = isNegative
            inTypeStep = true
            val tone = if (isNegative) quit else build
            binding.title.setText(R.string.create_kind_title)
            binding.subtitle.visibility = View.GONE
            binding.pill.setText(if (isNegative) R.string.editor_direction_quit else R.string.editor_direction_build)
            binding.pill.backgroundTintList = ColorStateList.valueOf(tone.soft)
            binding.pill.setTextColor(tone.ink)
            binding.pill.visibility = View.VISIBLE
            binding.buttonBack.setImageResource(R.drawable.ic_create_back)
            binding.buttonBack.setContentDescription(getString(R.string.create_back))
            binding.yesNoBody.setText(if (isNegative) R.string.create_yes_no_body_quit else R.string.create_yes_no_body_build)
            binding.yesNoExample.setText(
                if (isNegative) R.string.create_yes_no_example_quit else R.string.create_yes_no_example_build
            )
            binding.measurableExample.setText(
                if (isNegative) R.string.create_measurable_example_quit else R.string.create_measurable_example_build
            )
            tone(binding.yesNoIcon, binding.yesNoExample, tone)
            tone(binding.measurableIcon, binding.measurableExample, tone)
            tone(binding.timeOfDayIcon, binding.timeOfDayExample, tone)
            binding.buttonBuild.visibility = View.GONE
            binding.buttonQuit.visibility = View.GONE
            binding.buttonRecord.visibility = View.GONE
            binding.buttonYesNo.visibility = View.VISIBLE
            binding.buttonMeasurable.visibility = View.VISIBLE
            // A habit to break assumes "no entry = done", which a time cannot (see #165)
            binding.buttonTimeOfDay.visibility = if (isNegative) View.GONE else View.VISIBLE
        }

        fun showGoalStep() {
            inTypeStep = false
            binding.title.setText(R.string.create_goal_title)
            binding.subtitle.visibility = View.VISIBLE
            binding.pill.text = ""
            binding.pill.visibility = View.GONE
            binding.buttonBack.setImageResource(R.drawable.ic_editor_close)
            binding.buttonBack.setContentDescription(getString(R.string.editor_close))
            binding.buttonBuild.visibility = View.VISIBLE
            binding.buttonQuit.visibility = View.VISIBLE
            binding.buttonRecord.visibility = View.VISIBLE
            binding.buttonYesNo.visibility = View.GONE
            binding.buttonMeasurable.visibility = View.GONE
            binding.buttonTimeOfDay.visibility = View.GONE
        }

        binding.buttonBuild.setOnClickListener { showTypeStep(false) }
        binding.buttonQuit.setOnClickListener { showTypeStep(true) }

        // Measurable habit without a target: skips the yes/no or measurable step (see #166)
        binding.buttonRecord.setOnClickListener {
            editLauncher.launch(
                IntentFactory().startEditActivity(requireActivity(), HabitType.NUMERICAL.value, false, true, category)
            )
        }

        binding.buttonYesNo.setOnClickListener {
            editLauncher.launch(
                IntentFactory().startEditActivity(requireActivity(), HabitType.YES_NO.value, negative, false, category)
            )
        }

        binding.buttonMeasurable.setOnClickListener {
            editLauncher.launch(
                IntentFactory().startEditActivity(requireActivity(), HabitType.NUMERICAL.value, negative, false, category)
            )
        }

        binding.buttonTimeOfDay.setOnClickListener {
            editLauncher.launch(
                IntentFactory().startEditActivity(requireActivity(), HabitType.TIME_OF_DAY.value, false, false, category)
            )
        }

        // "Back" goes exactly one step (see #60)
        val back = { if (inTypeStep) showGoalStep() else dismiss() }
        (requireDialog() as? ComponentDialog)?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner) { back() }
        binding.buttonBack.setOnClickListener { back() }

        return binding.root
    }

    override fun onStart() {
        super.onStart()
        // Dark icons in the system bars on a light page. The window has no decor view before this.
        val window = requireDialog().window ?: return
        val background = TypedValue()
        requireView().context.theme.resolveAttribute(R.attr.editorBackground, background, true)
        val lightPage = ColorUtils.calculateLuminance(background.data) > 0.5
        val controller = WindowCompat.getInsetsController(window, requireView())
        controller.isAppearanceLightStatusBars = lightPage
        controller.isAppearanceLightNavigationBars = lightPage
    }
}
