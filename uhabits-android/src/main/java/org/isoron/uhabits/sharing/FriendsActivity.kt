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

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.habits.list.views.CheckmarkButtonViewFactory
import org.isoron.uhabits.activities.habits.list.views.CheckmarkPanelViewFactory
import org.isoron.uhabits.activities.habits.list.views.HabitCardListView
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.activities.habits.list.views.HabitCardViewState
import org.isoron.uhabits.activities.habits.list.views.HeaderState
import org.isoron.uhabits.activities.habits.list.views.HeaderView
import org.isoron.uhabits.activities.habits.list.views.NumberButtonViewFactory
import org.isoron.uhabits.activities.habits.list.views.NumberPanelViewFactory
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendCrypto
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.FriendsError
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.FriendsService
import org.isoron.uhabits.core.sharing.GrantInbox
import org.isoron.uhabits.core.sharing.InboxSync
import org.isoron.uhabits.core.sharing.IncomingGrant
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SuspiciousGrant
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.setupToolbar
import java.net.URI
import kotlin.math.max
import kotlin.math.min

/**
 * Habits that friends share with this device (#35). They use the same cards
 * as the own list, but are read-only: tapping does nothing, and they never
 * show up among one's own habits.
 */
class FriendsActivity : AppCompatActivity() {

    private lateinit var service: FriendsService
    private lateinit var inbox: GrantInbox
    private lateinit var connections: FriendConnections
    private var incoming: InboxSync? = null
    private lateinit var preferences: Preferences
    private lateinit var header: HeaderView
    private lateinit var content: LinearLayout
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val cards = mutableListOf<HabitCardView>()

    /** Friends' cards can be looked at, never toggled. */
    private val readOnly = object : HabitCardListView.Controller {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        service = component.friendsService
        inbox = component.grantInbox
        connections = component.friendConnections
        preferences = component.preferences

        // Inflated for its dark action bar theme, like the toolbar of the habit list.
        val toolbar = layoutInflater.inflate(R.layout.toolbar, null) as Toolbar
        header = HeaderView(this, preferences, component.midnightTimer)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, MATCH_PARENT, WRAP_CONTENT)
            addView(header, MATCH_PARENT, WRAP_CONTENT)
            addView(ScrollView(this@FriendsActivity).apply { addView(content) }, MATCH_PARENT, MATCH_PARENT)
        }
        setContentView(root)
        root.setupToolbar(
            toolbar = toolbar,
            title = getString(R.string.friends),
            color = PaletteColor(17),
            theme = root.currentTheme()
        )
        content.applyBottomInset()
        root.applyRootViewInsets()
        root.post { render() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_CONNECTIONS, Menu.NONE, R.string.friend_connections_manage)
        menu.add(Menu.NONE, MENU_REFRESH, Menu.NONE, R.string.refresh)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        MENU_CONNECTIONS -> {
            startActivity(Intent(this, FriendConnectionsActivity::class.java))
            true
        }
        MENU_REFRESH -> {
            refresh()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        scope.launch {
            // Grants first: a rotated key replaces a stale habit before it is read.
            val found = try {
                inbox.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("FriendsActivity", "Fetching the inbox failed", e)
                null
            }
            if (found != null) {
                incoming = found
                if (found.received.isNotEmpty()) {
                    Toast.makeText(
                        this@FriendsActivity,
                        resources.getQuantityString(R.plurals.inbox_received, found.received.size, found.received.size),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            service.sync()
            render()
        }
    }

    private fun buttonCount(): Int {
        val width = content.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val labelWidth = max((width / 3).toFloat(), content.dim(R.dimen.habitNameWidth))
        return min(MAX_BUTTONS, max(0, ((width - labelWidth) / content.dim(R.dimen.checkmarkWidth)).toInt()))
    }

    private fun render() {
        content.removeAllViews()
        cards.clear()
        val count = buttonCount()
        header.setState(HeaderState(buttonCount = count, maxDataOffset = 0))
        renderInbox()
        val shares = service.friendShares()
        if (shares.isEmpty() && incoming?.pending.isNullOrEmpty()) {
            content.addView(note(getString(R.string.friends_empty)))
            return
        }
        val pins = connections.pins()
        for (share in shares) {
            content.addView(ownerLabel(ownerOf(share, pins)))
            val habit = service.habitOf(share)
            if (habit == null) {
                content.addView(note(statusText(share) ?: getString(R.string.friends_loading, host(share.serverUrl))))
                continue
            }
            val card = HabitCardView(this, checkmarkPanels(), numberPanels(), readOnly)
            card.setState(
                HabitCardViewState(
                    record = ListHabitsPresenter.cardState(habit, -share.id, count, cheatDayHistory = preferences.cheatDayHistory),
                    selected = false,
                    buttonCount = count,
                    showStreak = preferences.isStreakFlameEnabled
                )
            )
            card.setOnLongClickListener {
                confirmLeave(share, habit.name)
                true
            }
            cards.add(card)
            content.addView(card, MATCH_PARENT, WRAP_CONTENT)
            statusText(share)?.let { content.addView(note(it)) }
        }
    }

    /** Whose habit this is, so that equally named habits of two friends can be told apart. */
    private fun ownerOf(share: FriendShare, pins: List<FriendPin>): String {
        if (share.friendshipId == null) return getString(R.string.friends_from_invite_link, host(share.serverUrl))
        val friend = share.friendIn(pins) ?: return getString(R.string.friends_unknown_friend, host(share.serverUrl))
        return nameOf(friend.displayName)
    }

    private fun ownerLabel(name: String) = note(name).apply {
        setTypeface(typeface, Typeface.BOLD)
        setPadding(paddingLeft, content.dp(12f).toInt(), paddingRight, 0)
    }

    private fun renderInbox() {
        val found = incoming ?: return
        for (grant in found.pending) {
            val name = nameOf(grant.friend.displayName)
            content.addView(note(getString(R.string.inbox_new_share, name)))
            content.addView(
                MaterialButton(this, null, R.attr.borderlessButtonStyle).apply {
                    text = getString(R.string.inbox_review)
                    setOnClickListener { review(grant) }
                }
            )
        }
        for (grant in found.suspicious) {
            content.addView(
                note(getString(R.string.inbox_suspicious, grantProblem(grant.reason))).apply {
                    setTextColor(WARNING_COLOR)
                }
            )
            content.addView(
                MaterialButton(this, null, R.attr.borderlessButtonStyle).apply {
                    text = getString(R.string.inbox_discard)
                    setOnClickListener { discard(grant) }
                }
            )
        }
    }

    private fun nameOf(name: String?): String = name?.takeIf { it.isNotBlank() } ?: getString(R.string.fc_unnamed)

    private fun grantProblem(reason: FriendsError): String = when (reason) {
        FriendsError.GRANT_SENDER_UNVERIFIED -> getString(R.string.inbox_problem_sender)
        FriendsError.PEER_KEY_CHANGED -> getString(R.string.share_friend_key_changed)
        FriendsError.FRIENDSHIP_NOT_FOUND -> getString(R.string.inbox_problem_unknown_friend)
        FriendsError.FRIENDSHIP_ENDED -> getString(R.string.fc_error_friendship_ended)
        FriendsError.GRANT_UNSEAL_FAILED -> getString(R.string.inbox_problem_unseal)
        else -> getString(R.string.inbox_problem_invalid)
    }

    /** The confirmation before a new share is accepted: who offers it, and what accepting means. */
    private fun review(grant: IncomingGrant) {
        val name = nameOf(grant.friend.displayName)
        val fingerprint = FriendCrypto.displayFingerprint(grant.friend.fingerprint, lineBreak = true)
        val verified = getString(if (grant.friend.verified) R.string.fc_verified else R.string.fc_not_verified)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.inbox_review_title, name))
            .setMessage(getString(R.string.inbox_review_message, name, verified, fingerprint))
            .setPositiveButton(R.string.fc_accept) { _, _ -> accept(grant) }
            .setNegativeButton(R.string.fc_decline) { _, _ -> discard(SuspiciousGrant(grant.serverUrl, grant.item, FriendsError.GRANT_INVALID)) }
            .setNeutralButton(R.string.inbox_later, null)
            .show()
    }

    private fun accept(grant: IncomingGrant) {
        scope.launch {
            try {
                inbox.accept(grant)
                incoming = incoming?.let { it.copy(pending = it.pending - grant) }
                ShareSyncWork.scheduleFriendsSync(this@FriendsActivity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FriendsException) {
                // Sealed to somebody else or malformed: it can never work, so it is removed from the inbox.
                incoming = incoming?.let { it.copy(pending = it.pending - grant) }
                discardQuietly(grant)
                showError(friendsErrorMessage(e.error) ?: getString(R.string.inbox_problem_unseal))
            } catch (e: SharingApiException) {
                if (!e.isTemporary) incoming = incoming?.let { it.copy(pending = it.pending - grant) }
                showError(grantErrorMessage(e, grant.serverUrl))
            }
            render()
        }
    }

    private fun discard(grant: SuspiciousGrant) {
        scope.launch {
            try {
                inbox.discard(grant.serverUrl, grant.item)
                incoming = incoming?.let {
                    it.copy(
                        pending = it.pending.filter { p -> p.item.grantId != grant.item.grantId },
                        suspicious = it.suspicious - grant
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SharingApiException) {
                showError(sharingErrorMessage(e, grant.serverUrl))
            }
            render()
        }
    }

    private suspend fun discardQuietly(grant: IncomingGrant) {
        try {
            inbox.discard(grant.serverUrl, grant.item)
        } catch (e: SharingApiException) {
            Log.w("FriendsActivity", "Could not discard a grant: ${e.status}")
        }
    }

    private fun grantErrorMessage(e: SharingApiException, server: String): String = when (e.friendsError) {
        FriendsError.GRANT_EXPIRED -> getString(R.string.inbox_error_expired)
        FriendsError.GRANT_ALREADY_REDEEMED -> getString(R.string.inbox_error_redeemed)
        FriendsError.GRANT_NOT_FOUND -> getString(R.string.inbox_error_not_found)
        FriendsError.KEY_ROTATED -> getString(R.string.inbox_error_rotated)
        FriendsError.SHARE_ENDED -> getString(R.string.share_friend_ended)
        FriendsError.FRIENDSHIP_ENDED -> getString(R.string.fc_error_friendship_ended)
        else -> sharingErrorMessage(e, server)
    }

    private fun showError(message: String) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun statusText(share: FriendShare): String? = when (share.status) {
        FriendShare.Status.ACTIVE -> null
        FriendShare.Status.INACTIVE -> getString(R.string.friends_status_inactive)
        FriendShare.Status.ENDED -> getString(R.string.friends_status_ended)
        FriendShare.Status.REMOVED -> getString(R.string.friends_status_removed)
        FriendShare.Status.STALE -> getString(R.string.friends_status_stale)
    }

    private fun confirmLeave(share: FriendShare, name: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.friends_leave_title, name))
            .setMessage(R.string.friends_leave_message)
            .setPositiveButton(R.string.friends_leave) { _, _ ->
                scope.launch {
                    service.leave(share)
                    render()
                }
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun checkmarkPanels() =
        CheckmarkPanelViewFactory(this, preferences, CheckmarkButtonViewFactory(this, preferences))

    private fun numberPanels() =
        NumberPanelViewFactory(this, preferences, NumberButtonViewFactory(this, preferences))

    private fun note(text: String) = TextView(this).apply {
        this.text = text
        val padding = content.dp(16f).toInt()
        setPadding(padding, content.dp(8f).toInt(), padding, content.dp(8f).toInt())
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        visibility = View.VISIBLE
    }

    private fun host(url: String): String = try {
        URI(url).host ?: url
    } catch (e: Exception) {
        url
    }

    private companion object {
        const val MENU_REFRESH = 2
        const val MENU_CONNECTIONS = 3
        const val MAX_BUTTONS = 7
        val WARNING_COLOR = android.graphics.Color.rgb(0xB0, 0x00, 0x20)
    }
}
