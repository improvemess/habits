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
package org.isoron.uhabits.healthconnect

import android.app.Activity
import android.os.Bundle
import org.isoron.uhabits.HabitsApplication

/**
 * Opened by Health Connect's own permission screen when the user taps the privacy-policy link
 * there (`androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` on Android 13 and below, routed
 * through the [ViewPermissionUsageActivity] alias on Android 14+). Health Connect's permission
 * screen requires an app to declare a handler for this intent at all, and refuses to show the
 * permission dialog otherwise ("App should support rationale intent, finishing!" in its logs) –
 * without this activity, [PermissionController.createRequestPermissionResultContract] launches
 * and immediately returns no granted permissions, with no dialog ever visible to the user.
 */
class HealthConnectRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (application as HabitsApplication).component
        startActivity(component.intentFactory.privacyPolicy(this))
        finish()
    }
}
