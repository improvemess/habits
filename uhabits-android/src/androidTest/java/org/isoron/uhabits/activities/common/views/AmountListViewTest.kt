/*
 * Copyright (C) 2026 Christoph Schmidtmeier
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

package org.isoron.uhabits.activities.common.views

import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Amount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class AmountListViewTest {
    private fun create(count: Int): AmountListView {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var view: AmountListView
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.AppBaseTheme)
            view = AmountListView(context)
            view.setAmounts((1..count).map { Amount(it * 1000, 8 * 60 + it) }, "ml")
        }
        return view
    }

    private fun texts(view: View): List<String> {
        val result = mutableListOf<String>()
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            if (v is TextView) result.add(v.text.toString())
            if (v is ViewGroup) (0 until v.childCount).forEach { walk(v.getChildAt(it)) }
        }
        walk(view)
        return result
    }

    @Test
    fun isHiddenWithoutAmounts() {
        assertEquals(View.GONE, create(0).visibility)
    }

    @Test
    fun showsASingleRowWithoutAnExpander() {
        val rows = texts(create(1))
        assertEquals(1 + 1, rows.size)
        assertTrue(rows[1].contains("1 ml"))
    }

    @Test
    fun foldsAfterTheLatestRowAndUnfoldsInPlace() {
        val view = create(5)
        // Only the newest row shows, four are behind the expander
        val folded = texts(view)
        assertEquals(1 + 1 + 1, folded.size)
        assertTrue(folded[1].contains("5 ml"))
        assertEquals("Show more", folded.last())
        assertFalse(view.expanded)

        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.setExpanded(true) }
        val unfolded = texts(view)
        assertEquals(1 + 5 + 1, unfolded.size)
        assertTrue(unfolded[5].contains("1 ml"))
        assertTrue(view.expanded)

        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.setExpanded(false) }
        assertEquals(folded, texts(view))
    }

    @Test
    fun colorsTheExpanderWithTheAccentColor() {
        val view = create(5)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync { view.accentColor = 0xFFE91E63.toInt() }
        fun toggleOf(v: View): TextView = (v as ViewGroup).getChildAt(3) as TextView
        assertEquals(0xFFE91E63.toInt(), toggleOf(view).currentTextColor)
        // The color survives folding and unfolding
        instrumentation.runOnMainSync { view.setExpanded(true) }
        assertEquals(0xFFE91E63.toInt(), toggleOf(view).currentTextColor)
    }
}
